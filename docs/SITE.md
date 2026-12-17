# Site do MihonWT

O [site](../site/) é estático e funciona em um subdiretório, inclusive em `/mihonwt/`. O HTML contém
as perguntas e os textos nos dois idiomas. O JavaScript controla a comparação e o guia de configuração.
As imagens são cópias dos materiais de `.github/assets/`. Atualize as duas pastas quando substituir a amostra.

## Testar

Na raiz do repositório, rode `python3 -m http.server 3000 --bind 127.0.0.1 --directory site` e acesse
`http://127.0.0.1:3000/` no mesmo computador. Confira o comparador com toque e teclado, as três configurações,
o seletor de idioma, o link para a versão mais recente e a leitura em tela estreita.

## Publicar no GitHub Pages

Em **Settings › Pages › Build and deployment**, selecione **GitHub Actions** como origem. O
[fluxo de publicação](../.github/workflows/pages.yml) envia apenas `site/` após mudanças no site ou no
próprio fluxo em `main`. Para a primeira publicação também é possível iniciar **GitHub Pages** pela aba
**Actions** em `main`. O endereço esperado é `https://lirouvictor.github.io/mihonwt/`, salvo domínio
personalizado. Verifique o endereço retornado pelo fluxo.

O botão de download aponta para `releases/latest`. O APK continua no fluxo de release.
O guia do site orienta o leitor. Não recebe chaves e não altera o aplicativo. Mantenha anexos, JSONs,
segredos e resultados de testes fora de `site/`.
