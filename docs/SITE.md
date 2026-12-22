# Site do MihonWT

O [site](../site/) é estático e funciona em um subdiretório, inclusive em `/mihonwt/`. O HTML contém
os textos nos dois idiomas. O JavaScript controla a troca de idioma, o comparador de exemplos e o guia de
configuração. O idioma inicial segue o navegador, e `?lang=pt` ou `?lang=en` o força. Em inglês, o comparador
abre num exemplo traduzido para inglês.

Os exemplos em `site/samples/` são cópias de `.github/assets/samples/`, usados pelos READMEs. Atualize as duas
pastas juntas. Cada exemplo é um print real do app, recortado da página e alinhado ao original no mesmo tamanho
(720 × 1111), para que o comparador sobreponha as duas imagens. A lista de pares fica em `site.js`.

## Testar

Na raiz do repositório, rode `python3 -m http.server 3000 --bind 127.0.0.1 --directory site` e acesse
`http://127.0.0.1:3000/` no mesmo computador. Confira o comparador com toque e teclado em cada par de exemplos, as três configurações,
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
